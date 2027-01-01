package org.openfy.app

import android.app.Application
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import uniffi.openfy_ffi.LibraryException
import uniffi.openfy_ffi.MusicLibrary
import uniffi.openfy_ffi.Track
import java.io.File

class LibraryModel(private val app: Application) : AndroidViewModel(app) {
    private val library by lazy {
        MusicLibrary(File(app.filesDir, "library.db").path, app.cacheDir.path)
    }
    var tracks by mutableStateOf(emptyList<Track>())
        private set
    var folders by mutableStateOf(emptyList<File>())
    var busy by mutableStateOf(false)
        private set
    var message by mutableStateOf("")

    init {
        load { tracks = withContext(Dispatchers.IO) { library.tracks() } }
    }

    private fun load(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        message = ""
        viewModelScope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (e: LibraryException) {
                message = when (e) {
                    is LibraryException.Database -> "Database unavailable: ${e.message}"
                    is LibraryException.Schema -> "Incompatible database version"
                    is LibraryException.File -> "Cannot read file: ${e.message}"
                    is LibraryException.InvalidData -> "Invalid data"
                    is LibraryException.Worker -> "Indexer unavailable"
                    is LibraryException.InvalidArgument -> "Invalid path"
                    is LibraryException.NotFound -> "Item not found"
                    is LibraryException.AlreadyExists -> "Item already exists"
                }
            } catch (e: Exception) {
                message = e.localizedMessage ?: "Unable to load library"
            } finally {
                busy = false
            }
        }
    }

    // MediaStore exposes direct file paths on Android 11 and later.
    @Suppress("DEPRECATION")
    fun choose() = load {
        folders = withContext(Dispatchers.IO) {
            val result = sortedSetOf<File>()
            val music = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC)
            if (music.isDirectory) result.add(music)
            app.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.Audio.Media.DATA), null, null, null
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    cursor.getString(0)?.let { File(it).parentFile }?.let { result.add(it) }
                }
            }
            result.toList()
        }
        if (folders.isEmpty()) message = "No audio folders found"
    }

    fun toggleFavorite(track: Track) = load {
        val updated = track.copy(favorite = !track.favorite)
        withContext(Dispatchers.IO) { library.setFavorite(track.id, updated.favorite) }
        tracks = tracks.map { if (it.id == track.id) updated else it }
    }

    fun scan(folder: File) = load {
        folders = emptyList()
        val (report, updated) = withContext(Dispatchers.IO) {
            library.scan(folder.path) to library.tracks()
        }
        tracks = updated
        message = "${report.indexed} tracks indexed, ${report.errors.size} errors"
    }
}
