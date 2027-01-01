package org.openfy.app

import android.content.ComponentName
import android.net.Uri
import android.os.Bundle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import org.openfy.app.ui.screens.UpdateChecker
import org.openfy.app.ui.screens.Stage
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
    private val checker by viewModels<UpdateChecker>()
    private val model by viewModels<LibraryModel>()
    private var controller by mutableStateOf<MediaController?>(null)
    private var connection: com.google.common.util.concurrent.ListenableFuture<MediaController>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        NetworkAccess.setOfflineMode(getSharedPreferences("display", 0).getBoolean("offline", false))
        lifecycle.addObserver(LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && !NetworkAccess.offline && checker.stage == Stage.Permission &&
                packageManager.canRequestPackageInstalls()) checker.install(this)
        })
        setContent {
            LaunchedEffect(Unit) {
                if (!NetworkAccess.offline) checker.checkForUpdates(silent = true)
            }
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides this@MainActivity) {
                LocalizedContent {
                    OpenFyTheme { LibraryScreen(model, controller) }
                }
            }
        }
    }

    private var shake: ShakeSkip? = null
    private val shakePreference = android.content.SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
        if (key == "shake") shake?.enable(prefs.getBoolean("shake", false))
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
                    val prefs = audioPreferences()
                    prefs.registerOnSharedPreferenceChangeListener(shakePreference)
                    shake = ShakeSkip(this@MainActivity, future.get()).apply {
                        enable(prefs.getBoolean("shake", false))
                    }
                } catch (e: Exception) {
                    model.message = R.string.audio_service_unavailable
                }
            }
        }, androidx.core.content.ContextCompat.getMainExecutor(this))
    }

    override fun onStop() {
        audioPreferences().unregisterOnSharedPreferenceChangeListener(shakePreference)
        shake?.enable(false)
        shake = null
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
        .setExtras(android.os.Bundle().apply { gainDb?.let { putFloat("gainDb", it) } })
        .setArtworkUri(cover?.let { Uri.fromFile(File(it)) })
        .build())
    .build()
