package org.openfy.app

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import uniffi.openfy_ffi.Track

internal fun Context.history() = getSharedPreferences("playback", Context.MODE_PRIVATE)

private fun month() = java.time.YearMonth.now().toString()

internal class PlaybackHistory(context: Context) : Player.Listener {
    private val preferences = context.history()
    private var counted = false
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private var started: Long? = null
    private var listeningId: String? = null
    private var period = month()
    private val checkpoint = Runnable {
        flush()
        begin()
    }

    private fun begin() {
        period = month()
        started = android.os.SystemClock.elapsedRealtime()
        handler.postDelayed(checkpoint, 15000)
    }

    fun flush() {
        handler.removeCallbacks(checkpoint)
        val start = started ?: return
        started = null
        val elapsed = android.os.SystemClock.elapsedRealtime() - start
        val trackKey = "time:$listeningId"
        val monthKey = "elapsedMs:$period"
        preferences.edit()
            .putLong(trackKey, preferences.getLong(trackKey, 0) + elapsed)
            .putLong(monthKey, preferences.getLong(monthKey, 0) + elapsed)
            .apply()
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        flush()
        counted = false
    }

    override fun onEvents(player: Player, events: Player.Events) {
        record(player)
    }

    fun record(player: Player) {
        if (!player.isPlaying) {
            flush()
            return
        }
        val id = player.currentMediaItem?.mediaId ?: return
        if (started == null) {
            listeningId = id
            begin()
        }
        if (counted) return
        counted = true
        val key = "${month()}:$id"
        val recent = preferences.getString("recent", "").orEmpty().split(',')
            .filter { it.isNotEmpty() && it != id }
        preferences.edit()
            .putLong(key, preferences.getLong(key, 0) + 1)
            .putLong(id, preferences.getLong(id, 0) + 1)
            .putString("recent", (listOf(id) + recent).take(30).joinToString(","))
            .apply()
    }
}

internal data class HomeTracks(
    val recent: List<Track>,
    val most: List<Track>,
    val lifetime: Map<String, Long>,
    val plays: Map<String, Long>,
    val listening: Map<String, Long>,
    val monthly: List<Track>,
    val leader: String?,
    val minutes: Long
)

@Composable
internal fun rememberHome(tracks: List<Track>): HomeTracks {
    val preferences = LocalContext.current.history()
    var revision by remember { mutableIntStateOf(0) }
    DisposableEffect(preferences) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key == "recent" || key.toLongOrNull() != null || key?.startsWith("elapsedMs:") == true) revision++
        }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        onDispose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val byId = remember(tracks) { tracks.associateBy { it.id.toString() } }
    val period = month()
    return remember(byId, revision, period) {
        val snapshot = preferences.all
        val recent = preferences.getString("recent", "").orEmpty().split(',').mapNotNull(byId::get)
        val lifetime = mutableMapOf<String, Long>()
        val listening = mutableMapOf<String, Long>()
        val counts = mutableMapOf<String, Long>()
        val prefix = "$period:"
        for ((key, value) in snapshot) {
            if (value !is Long) continue
            when {
                key in byId -> lifetime[key] = value
                key.startsWith("time:") -> listening[key.removePrefix("time:")] = value
                key.startsWith(prefix) -> counts[key.removePrefix(prefix)] = value
            }
        }
        fun ranked(plays: Map<String, Long>) = plays.keys.mapNotNull(byId::get)
            .sortedByDescending { plays.getValue(it.id.toString()) }

        val monthly = ranked(counts)
        val leader = monthly.groupBy { it.artist }.maxByOrNull { (_, songs) ->
            songs.sumOf { counts.getValue(it.id.toString()) }
        }?.key
        HomeTracks(
            recent.take(10), ranked(lifetime).take(10), lifetime, counts, listening,
            monthly.take(5), leader, preferences.getLong("elapsedMs:$period", 0) / 60000
        )
    }
}
