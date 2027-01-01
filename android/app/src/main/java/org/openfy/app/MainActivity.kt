package org.openfy.app

import android.content.ComponentName
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.activity.enableEdgeToEdge
import org.openfy.app.ui.theme.OpenFyTheme
import org.openfy.app.ui.screens.LibraryScreen
import org.openfy.app.ui.screens.LocalizedContent
import androidx.compose.runtime.*
import androidx.media3.common.*
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import java.io.File
import uniffi.openfy_ffi.Track

class MainActivity : ComponentActivity() {
    private val model by viewModels<LibraryModel>()
    private var controller by mutableStateOf<MediaController?>(null)
    private var connection: com.google.common.util.concurrent.ListenableFuture<MediaController>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides this@MainActivity) {
                LocalizedContent {
                    OpenFyTheme { LibraryScreen(model, controller) }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        val token = SessionToken(this, ComponentName(this, OpenFyMediaService::class.java))
        val future = MediaController.Builder(this, token).buildAsync()
        connection = future
        future.addListener({
            if (connection === future) {
                try {
                    controller = future.get()
                } catch (e: Exception) {
                    model.message = R.string.audio_service_unavailable
                }
            }
        }, androidx.core.content.ContextCompat.getMainExecutor(this))
    }

    override fun onStop() {
        controller = null
        connection?.let { MediaController.releaseFuture(it) }
        connection = null
        super.onStop()
    }
}

internal fun Track.item(): MediaItem = MediaItem.Builder()
    .setMediaId(id.toString())
    .setUri(Uri.fromFile(File(path)))
    .setMediaMetadata(MediaMetadata.Builder()
        .setTitle(title)
        .setArtist(artist)
        .setAlbumTitle(album)
        .setArtworkUri(cover?.let { Uri.fromFile(File(it)) })
        .build())
    .build()
