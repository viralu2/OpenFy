@file:OptIn(coil.annotation.ExperimentalCoilApi::class)

package org.openfy.app.ui.screens

import android.content.Context
import android.text.format.Formatter
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import coil.imageLoader
import kotlinx.coroutines.*
import org.openfy.app.R
import java.io.File

private val coverName = Regex("[a-f0-9]{64}")

private fun Context.images() = sequence {
    yieldAll(cacheDir.listFiles().orEmpty().filter { it.isFile && coverName.matches(it.name) })
    yieldAll(artistImages(cacheDir).listFiles().orEmpty().filter { it.isFile && it.extension != "part" })
}

private data class Usage(val images: Long, val downloads: Long, val database: Long)

private fun Context.usage(): Usage {
    val size = images().sumOf { it.length() } + (imageLoader.diskCache?.size ?: 0L)
    val downloads = getSharedPreferences("downloads", 0).all.keys.sumOf { File(it).length() }
    val database = filesDir.listFiles().orEmpty().filter {
        it.name == "library.db" || it.name.startsWith("library.db-")
    }.sumOf { it.length() }
    return Usage(size, downloads, database)
}

@Composable
internal fun StorageSection() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var usage by remember { mutableStateOf<Usage?>(null) }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(context) { usage = withContext(Dispatchers.IO) { context.usage() } }
    Section(R.string.storage_cache) {
        usage?.let {
            fun format(bytes: Long) = Formatter.formatFileSize(context, bytes)
            Text(stringResource(R.string.usage_summary, format(it.images + it.downloads + it.database),
                format(it.images), format(it.downloads), format(it.database)))
        }
        Button(enabled = !busy && usage != null, onClick = {
            busy = true
            scope.launch {
                val freed = withContext(Dispatchers.IO) {
                    val before = context.usage().images
                    context.imageLoader.diskCache?.clear()
                    context.imageLoader.memoryCache?.clear()
                    context.images().forEach { it.delete() }
                    usage = context.usage()
                    (before - requireNotNull(usage).images).coerceAtLeast(0)
                }
                busy = false
                snackbar.showSnackbar(context.getString(R.string.images_freed, freed / 1e6))
            }
        }) { Text(stringResource(R.string.clear_images)) }
        SnackbarHost(snackbar)
    }
}
