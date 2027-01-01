package org.openfy.app

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import uniffi.openfy_ffi.Track

private fun Context.history() = getSharedPreferences("playback", Context.MODE_PRIVATE)

internal class PlaybackHistory(context: Context) : Player.Listener {
    private val preferences = context.history()
    private var counted = false

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        counted = false
    }

    override fun onEvents(player: Player, events: Player.Events) {
        record(player)
    }

    fun record(player: Player) {
        if (counted || !player.isPlaying) return
        val id = player.currentMediaItem?.mediaId ?: return
        counted = true
        val recent = preferences.getString("recent", "").orEmpty().split(',')
            .filter { it.isNotEmpty() && it != id }
        preferences.edit()
            .putLong(id, preferences.getLong(id, 0) + 1)
            .putString("recent", (listOf(id) + recent).take(30).joinToString(","))
            .apply()
    }
}

internal data class HomeTracks(val recent: List<Track>, val most: List<Track>)

@Composable
internal fun rememberHome(tracks: List<Track>): HomeTracks {
    val preferences = LocalContext.current.history()
    var revision by remember { mutableIntStateOf(0) }
    DisposableEffect(preferences) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == "recent" || key?.toLongOrNull() != null) revision++
        }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        onDispose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return remember(tracks, revision) {
        val byId = tracks.associateBy { it.id.toString() }
        val recent = preferences.getString("recent", "").orEmpty().split(',').mapNotNull(byId::get)
        val most = preferences.all.mapNotNull { (id, count) ->
            byId[id]?.let { it to (count as? Long ?: 0L) }
        }.sortedByDescending { it.second }.take(10).map { it.first }
        HomeTracks(recent.take(10), most)
    }
}
