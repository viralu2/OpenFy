package org.openfy.app.ui.screens

import android.media.MediaPlayer
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import kotlinx.coroutines.*
import org.openfy.app.R
import org.openfy.app.LibraryModel
import org.openfy.app.CatalogRelease
import org.openfy.app.Recording
import org.openfy.app.catalogs
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.platform.LocalContext

@Composable
internal fun Sources(model: LibraryModel, player: Player?, close: () -> Unit) {
    if (org.openfy.app.ui.theme.LocalDisplay.current.offline) {
        BackHandler(onBack = close)
        Column(Modifier.padding(vertical = 16.dp)) {
            Text(stringResource(R.string.offline_active))
        }
        return
    }
    val context = LocalContext.current
    val sources = remember { context.catalogs() }
    var provider by remember { mutableStateOf(sources.first()) }
    var query by remember { mutableStateOf("") }
    var search by remember { mutableStateOf("") }
    var release by remember { mutableStateOf<CatalogRelease?>(null) }
    var releases by remember { mutableStateOf(emptyList<CatalogRelease>()) }
    var songs by remember { mutableStateOf(emptyList<Recording>()) }
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    var preview by remember { mutableStateOf<Recording?>(null) }
    var previewFailed by remember { mutableStateOf(false) }
    var folder by remember { mutableStateOf(model.defaultDestination) }
    var menu by remember { mutableStateOf(false) }
    val destinations = remember(model.selected) {
        val root = model.musicDirectory.path + java.io.File.separator
        listOf(model.defaultDestination) + model.selected.filter {
            android.os.Build.VERSION.SDK_INT >= 30 && it.startsWith(root) && java.io.File(it).canonicalPath == it
        }.map { java.io.File(it) }.filter { it != model.defaultDestination }
    }
    val back = {
        preview = null
        if (release != null) release = null else close()
    }
    BackHandler { back() }
    LaunchedEffect(provider, search, release, retry) {
        loading = true
        failed = false
        songs = emptyList()
        val selected = release
        try {
            if (selected == null) releases = withContext(Dispatchers.IO) { provider.browse(search) }
            else songs = withContext(Dispatchers.IO) { provider.recordings(selected) }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            failed = true
        } finally {
            loading = false
        }
    }
    var resumeLocal by remember(player) { mutableStateOf(false) }
    val sample = preview
    if (sample != null) DisposableEffect(sample, player) {
        val audio = MediaPlayer()
        if (player?.playWhenReady == true) resumeLocal = true
        player?.pause()
        fun stop(error: Boolean) {
            previewFailed = error
            preview = null
        }
        try {
            audio.setOnPreparedListener { it.start() }
            audio.setOnCompletionListener { stop(false) }
            audio.setOnErrorListener { _, _, _ -> stop(true); true }
            audio.setDataSource(sample.url)
            audio.prepareAsync()
        } catch (error: Exception) {
            stop(true)
        }
        onDispose {
            audio.release()
            if (resumeLocal && preview == null) {
                player?.play()
                resumeLocal = false
            }
        }
    }
    LaunchedEffect(player) {
        if (player == null) preview = null
    }
    val links = LocalUriHandler.current
    Column(Modifier.fillMaxSize()) {
        if (release != null) Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(back) { Icon(Icons.Default.ChevronLeft, stringResource(R.string.back)) }
            Text(stringResource(R.string.back), style = MaterialTheme.typography.titleLarge)
        }
        Text(stringResource(R.string.rights), style = MaterialTheme.typography.bodySmall)
        if (release == null) {
            Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                sources.forEach { source ->
                    FilterChip(provider == source, { provider = source }, {
                        Text(source.title)
                    })
                }
            }
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text(stringResource(R.string.search_catalog)) },
                trailingIcon = {
                    IconButton({ search = query.trim(); retry++ }) {
                        Icon(Icons.Default.Search, stringResource(R.string.search))
                    }
                })
            Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                val genres = listOf(R.string.all_genres to "", R.string.genre_ambient to "ambient",
                    R.string.electronic to "electronic", R.string.genre_jazz to "jazz",
                    R.string.genre_classical to "classical", R.string.rock to "rock")
                genres.forEach { (label, term) ->
                    FilterChip(search == term, { query = ""; search = term }, { Text(stringResource(label)) })
                }
            }
            Text(stringResource(if (search.isBlank()) R.string.indie_trending else R.string.results),
                Modifier.padding(vertical = 12.dp), style = MaterialTheme.typography.titleMedium)
        } else {
            Text(release?.title.orEmpty(), fontWeight = FontWeight.Bold, maxLines = 2)
            Box {
                TextButton({ menu = true }, enabled = !model.busy) {
                    Icon(Icons.Default.FolderOpen, null)
                    Text(stringResource(R.string.destination, folder.path), maxLines = 2)
                }
                DropdownMenu(menu, { menu = false }) {
                    destinations.forEach { path ->
                        DropdownMenuItem({ Text(path.path) }, { folder = path; menu = false })
                    }
                }
            }
        }
        val total = model.downloadSize
        if (total > 0) {
            val received = model.downloadedBytes
            LinearProgressIndicator({ received.toFloat() / total }, Modifier.fillMaxWidth())
            Text(stringResource(R.string.recording_progress, received / 1e6, total / 1e6, received * 100 / total))
        } else if (model.message != 0) Text(stringResource(model.message, *model.arguments))
        if (previewFailed) Text(stringResource(R.string.playback_failed))
        when {
            loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
            failed -> TextButton({ retry++ }) { Text(stringResource(R.string.source_error)) }
            release == null -> LazyColumn {
                if (releases.isEmpty()) item { Text(stringResource(R.string.no_results)) }
                items(releases) { entry ->
                    Card({ release = entry }, Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                        ListItem(headlineContent = { Text(entry.title) },
                            supportingContent = { Text(entry.artist) },
                            trailingContent = { Icon(Icons.Default.ChevronRight, null) })
                    }
                }
            }
            else -> LazyColumn {
                if (songs.isEmpty()) item { Text(stringResource(R.string.no_results)) }
                items(songs) { song ->
                    Card(Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
                        Text(song.title, Modifier.padding(12.dp), fontWeight = FontWeight.Bold)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton({ links.openUri(song.license) }) { Text(stringResource(R.string.cc_zero)) }
                            Spacer(Modifier.weight(1f))
                            IconButton({
                                previewFailed = false
                                preview = if (sample == song) null else song
                            }, enabled = player != null) {
                                if (sample == song) Icon(Icons.Default.Stop, stringResource(R.string.stop_sample))
                                else Icon(Icons.Default.PlayArrow, stringResource(R.string.preview_song))
                            }
                            IconButton({ model.download(song, folder) }, enabled = !model.busy) {
                                Icon(Icons.Default.Download, stringResource(R.string.get_song))
                            }
                        }
                    }
                }
            }
        }
    }
}
