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
    var playlists by mutableStateOf(emptyList<uniffi.openfy_ffi.LocalPlaylist>())
        private set
    private val sources = app.getSharedPreferences("sources", 0)
    var selected by mutableStateOf(sources.getStringSet("paths", emptySet()).orEmpty().toSortedSet())
        private set
    var progress by mutableStateOf(0f)
        private set

    fun selectFolder(path: String) {
        if (busy) return
        selected = (if (path in selected) selected - path else selected + path).toSortedSet()
        sources.edit().putStringSet("paths", selected).apply()
    }

    var folders by mutableStateOf(emptyList<File>())
    var busy by mutableStateOf(false)
        private set
    var message by mutableStateOf(0)
    var arguments = emptyArray<Any>()

    init {
        load {
            tracks = withContext(Dispatchers.IO) { library.tracks() }
            playlists = withContext(Dispatchers.IO) { library.playlists() }
        }
    }

    private fun load(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        message = 0
        viewModelScope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (e: LibraryException) {
                message = when (e) {
                    is LibraryException.Database -> R.string.database_unavailable
                    is LibraryException.Schema -> R.string.incompatible_database_version
                    is LibraryException.File -> R.string.cannot_read_file
                    is LibraryException.InvalidData -> R.string.invalid_data
                    is LibraryException.Worker -> R.string.indexer_unavailable
                    is LibraryException.InvalidArgument -> R.string.invalid_path
                    is LibraryException.NotFound -> R.string.item_not_found
                    is LibraryException.AlreadyExists -> R.string.item_already_exists
                }
            } catch (e: Exception) {
                message = R.string.unable_to_load_library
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
            val downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            app.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.Audio.Media.DATA), null, null, null
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    cursor.getString(0)?.let { File(it).parentFile }?.let { result.add(it) }
                }
            }
            listOf(music, downloads) + result
        }
        if (folders.isEmpty()) message = R.string.no_audio_folders_found
    }

    fun toggleFavorite(track: Track) = load {
        val updated = track.copy(favorite = !track.favorite)
        withContext(Dispatchers.IO) { library.setFavorite(track.id, updated.favorite) }
        tracks = tracks.map { if (it.id == track.id) updated else it }
    }

    val musicDirectory = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC)
    val defaultDestination = if (android.os.Build.VERSION.SDK_INT >= 30) musicDirectory
        else File(app.getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: app.filesDir, "OpenFy")

    var downloadSize by mutableStateOf(0L)
        private set
    var downloadedBytes by mutableStateOf(0L)
        private set

    internal fun download(song: Recording, folder: File) = load {
        downloadedBytes = 0L
        downloadSize = song.size
        try {
            val file = withContext(Dispatchers.IO) {
                val saved = app.saveRecording(song, folder) { bytes ->
                    downloadedBytes = bytes
                }
                app.getSharedPreferences("downloads", 0).edit().putBoolean(saved.path, true).apply()
                saved
            }
            if (folder.path !in selected) {
                selected = (selected + folder.path).toSortedSet()
                sources.edit().putStringSet("paths", selected).apply()
            }
            tracks = withContext(Dispatchers.IO) {
                library.scan(file.path)
                library.tracks()
            }
            message = if (tracks.any { it.path == file.canonicalPath }) R.string.saved_song else R.string.index_failed
        } catch (error: java.io.IOException) {
            message = R.string.save_failed
        } catch (error: SecurityException) {
            message = R.string.save_failed
        } finally {
            downloadSize = 0L
        }
    }

    fun scanAll() = load {
        var indexed = 0L
        var errors = 0
        progress = 0f
        selected.forEachIndexed { index, path ->
            try {
                val report = withContext(Dispatchers.IO) { library.scan(path) }
                indexed += report.indexed.toLong()
                errors += report.errors.size
            } catch (error: LibraryException.File) {
                errors++
            }
            progress = (index + 1f) / selected.size
        }
        tracks = withContext(Dispatchers.IO) { library.tracks() }
        arguments = arrayOf<Any>(indexed.toString(), errors)
        message = R.string.report
    }
}
