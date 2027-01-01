package org.openfy.app.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.openfy.app.LibraryModel
import org.openfy.app.R
import org.openfy.app.SpotifyAccessError

@Composable
internal fun MissingTracks(model: LibraryModel) {
    var visible by remember { mutableStateOf(false) }
    TextButton(onClick = { visible = true }) { Text(stringResource(R.string.missing_tracks)) }
    if (!visible) return
    val scope = rememberCoroutineScope()
    var link by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<List<String>?>(null) }
    var error by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(false) }
    fun compare(uri: Uri?) {
        loading = true
        error = 0
        scope.launch {
            try {
                result = model.missingTracks(uri, name.trim(), link, token)
                token = ""
            } catch (e: CancellationException) {
                throw e
            } catch (e: SpotifyAccessError) {
                error = R.string.spotify_denied
            } catch (e: Exception) {
                error = if (uri == null) R.string.spotify_failed else R.string.export_failed
            } finally {
                loading = false
            }
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
        if (it != null) compare(it)
    }
    AlertDialog(
        onDismissRequest = { visible = false },
        title = { Text(stringResource(R.string.missing_tracks)) },
        text = {
            val rows = result
            LazyColumn(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item { Text(stringResource(if (model.allTracks.isEmpty()) R.string.scan_a_folder_to_add_tracks else R.string.match_hint)) }
                when {
                    loading -> item { LinearProgressIndicator() }
                    rows != null -> {
                        item { Text(stringResource(R.string.missing_count, rows.size)) }
                        items(rows) { Text(it) }
                    }
                    else -> item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(name, { name = it }, singleLine = true,
                                label = { Text(stringResource(R.string.export_name)) })
                            Button(onClick = { picker.launch(arrayOf("*/*")) }) {
                                Text(stringResource(R.string.compare_file))
                            }
                            HorizontalDivider()
                            OutlinedTextField(link, { link = it }, singleLine = true,
                                label = { Text(stringResource(R.string.spotify_link)) })
                            OutlinedTextField(token, { token = it }, singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                                label = { Text(stringResource(R.string.spotify_token)) })
                            Button(onClick = { compare(null) }, enabled = link.isNotBlank() && token.isNotBlank()) {
                                Text(stringResource(R.string.compare_link))
                            }
                            if (error != 0) Text(stringResource(error), color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { visible = false }) { Text(stringResource(android.R.string.ok)) }
        }
    )
}
