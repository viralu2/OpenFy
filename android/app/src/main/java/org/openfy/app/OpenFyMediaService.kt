package org.openfy.app

import android.app.PendingIntent
import android.content.Intent
import android.content.SharedPreferences
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

@UnstableApi
class OpenFyMediaService : MediaSessionService(), SharedPreferences.OnSharedPreferenceChangeListener {
    private lateinit var session: MediaSession
    private lateinit var active: ExoPlayer
    private lateinit var standby: ExoPlayer
    private val handler = Handler(Looper.getMainLooper())
    private val prefs by lazy { audioPreferences() }
    private var effects: SoundEffects? = null
    private var fadeMs = 0L
    private var target = C.INDEX_UNSET
    private var overlap = 0L
    private fun level(deck: ExoPlayer): Float {
        if (!prefs.getBoolean("normalize", false)) return 1f
        val gain = deck.currentMediaItem?.mediaMetadata?.extras?.getFloat("gainDb", 0f) ?: 0f
        // Reserve 6 dB for quieter tracks and never amplify above unity.
        return Math.pow(10.0, (gain.coerceIn(-24f, 6f) - 6.0) / 20.0).toFloat()
    }
    private val attributes = AudioAttributes.Builder()
        .setUsage(C.USAGE_MEDIA)
        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
        .build()

    private lateinit var history: PlaybackHistory
    private val listener = object : Player.Listener {
        private var pauseReason = 0

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            pauseReason = reason
        }

        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            bindEffects()
        }

        override fun onEvents(player: Player, events: Player.Events) {
            if (player !== active) return
            if (events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION) ||
                (player.isPlaying && events.contains(Player.EVENT_IS_PLAYING_CHANGED))) {
                bindEffects()
            }
            if (sleepMode == -1 && (player.playbackState == Player.STATE_ENDED ||
                    pauseReason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM &&
                    events.contains(Player.EVENT_PLAY_WHEN_READY_CHANGED))) {
                expire()
            }
            if (events.containsAny(Player.EVENT_POSITION_DISCONTINUITY, Player.EVENT_TIMELINE_CHANGED,
                    Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED, Player.EVENT_REPEAT_MODE_CHANGED,
                    Player.EVENT_PLAYBACK_PARAMETERS_CHANGED) || !player.playWhenReady) {
                cancelFade()
            } else if (!player.isPlaying) {
                standby.pause()
            }
            if (events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION)) active.volume = level(active)
            schedule()
        }
    }

    override fun onCreate() {
        super.onCreate()
        val id = runCatching { getSystemService(AudioManager::class.java).generateAudioSessionId() }
            .getOrDefault(0)
        fun deck(focus: Boolean) = ExoPlayer.Builder(this)
            .setAudioAttributes(attributes, focus)
            .setHandleAudioBecomingNoisy(true)
            .build().apply { if (id > 0) setAudioSessionId(id) }
        active = deck(true)
        standby = deck(false)
        active.addListener(listener)
        history = PlaybackHistory(this)
        active.addListener(history)
        bindEffects()
        val activity = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        session = MediaSession.Builder(this, active).setSessionActivity(activity).build()
        prefs.registerOnSharedPreferenceChangeListener(this)
        onSharedPreferenceChanged(prefs, null)
    }

    override fun onSharedPreferenceChanged(preferences: SharedPreferences, key: String?) {
        if (key == "normalize") {
            cancelFade()
            active.volume = level(active)
            schedule()
            return
        }
        if (key == null || key == "fade") {
            cancelFade()
            fadeMs = prefs.getInt("fade", 0).coerceIn(0, 12) * 1000L
            schedule()
        } else if (key == "locale" || key == "shake") return
        if (key == "sleep" || key == null) configureSleep()
        bindEffects(retry = key == "enabled")
    }

    private fun bindEffects(retry: Boolean = true) {
        val id = active.audioSessionId
        if (id <= 0 || !prefs.getBoolean("enabled", false)) {
            effects?.release()
            effects = null
            if (id <= 0) android.util.Log.w("OpenFyFX", "Waiting for a valid audio session")
            return
        }
        if (effects?.sessionId != id) {
            effects?.release()
            effects = SoundEffects(id).also { it.bind() }
        }
        else if (retry) effects?.bind()
        effects?.apply(prefs)
    }

    private var sleepMode = 0
    private val timeout = Runnable { expire() }

    private fun configureSleep() {
        handler.removeCallbacks(timeout)
        sleepMode = prefs.getInt("sleep", 0)
        active.setPauseAtEndOfMediaItems(sleepMode == -1)
        if (sleepMode == -1) cancelFade()
        if (sleepMode > 0) {
            val remaining = prefs.getLong("deadline", 0) - System.currentTimeMillis()
            if (remaining <= 0) expire() else handler.postDelayed(timeout, remaining)
        }
        schedule()
    }

    private fun expire() {
        prefs.edit().remove("sleep").remove("deadline").apply()
        cancelFade()
        active.pause()

    }

    private fun cancelFade() {
        if (target == C.INDEX_UNSET) return
        target = C.INDEX_UNSET
        standby.stop()
        standby.clearMediaItems()
        standby.pause()
        active.volume = level(active)
        overlap = 0
    }

    private fun schedule(delay: Long = 0) {
        handler.removeCallbacks(tick)
        if (sleepMode != -1 && fadeMs > 0 && active.isPlaying) handler.postDelayed(tick, delay)
    }

    private val tick = Runnable { advanceFade() }

    private fun advanceFade() {
        val duration = active.duration
        val next = active.nextMediaItemIndex
        if (!active.isPlaying || duration <= 0 || next == C.INDEX_UNSET ||
            active.repeatMode == Player.REPEAT_MODE_ONE) return

        val left = duration - active.currentPosition
        val window = minOf(fadeMs, duration / 2)
        if (left > window + 2000) {
            schedule(250)
            return
        }
        if (target == C.INDEX_UNSET) {
            target = next
            standby.playbackParameters = active.playbackParameters
            standby.volume = 0f
            standby.setMediaItem(active.getMediaItemAt(next))
            standby.prepare()
        }
        if (standby.playerError != null || standby.playbackState == Player.STATE_ENDED) {
            cancelFade()
            return
        }
        if (standby.playbackState != Player.STATE_READY || standby.duration <= 0) {
            active.volume = level(active)
            schedule(30)
            return
        }
        val span = minOf(window, standby.duration / 2)
        if (left > span) {
            schedule(30)
            return
        }
        if (span < 150 || (overlap == 0L && left < 100)) {
            cancelFade()
            return
        }
        if (overlap == 0L) overlap = left
        if (!standby.playWhenReady) standby.play()
        val fraction = (1f - left.toFloat() / overlap).coerceIn(0f, 1f)
        active.volume = level(active) * (1f - fraction)
        standby.volume = level(standby) * fraction
        if (left <= 55 && standby.isPlaying) finishFade() else schedule(16)
    }

    private fun finishFade() {
        val outgoing = active
        val incoming = standby
        // Keep the playing item in place so the incoming decoder retains its position.
        val queue = List(outgoing.mediaItemCount) { outgoing.getMediaItemAt(it) }
        incoming.addMediaItems(0, queue.take(target))
        incoming.addMediaItems(queue.drop(target + 1))
        incoming.repeatMode = outgoing.repeatMode
        if (outgoing.shuffleModeEnabled) {
            val timeline = outgoing.currentTimeline
            var index = timeline.getFirstWindowIndex(true)
            val order = IntArray(queue.size) {
                val current = index
                index = timeline.getNextWindowIndex(index, Player.REPEAT_MODE_OFF, true)
                current
            }
            incoming.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(order, System.nanoTime()))
        }
        incoming.shuffleModeEnabled = outgoing.shuffleModeEnabled
        outgoing.removeListener(listener)
        history.flush()
        outgoing.removeListener(history)
        outgoing.pause()
        outgoing.setAudioAttributes(attributes, false)
        incoming.setAudioAttributes(attributes, true)
        incoming.volume = level(incoming)
        active = incoming
        bindEffects()
        standby = outgoing
        target = C.INDEX_UNSET
        overlap = 0
        session.setPlayer(incoming)
        incoming.addListener(listener)
        history = PlaybackHistory(this)
        incoming.addListener(history)
        history.record(incoming)
        outgoing.stop()
        outgoing.clearMediaItems()
        outgoing.shuffleModeEnabled = false
        outgoing.repeatMode = Player.REPEAT_MODE_OFF
        outgoing.volume = 0f
        schedule()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session

    override fun onDestroy() {
        prefs.unregisterOnSharedPreferenceChangeListener(this)
        history.flush()
        active.removeListener(listener)
        handler.removeCallbacks(tick)
        handler.removeCallbacks(timeout)
        session.release()
        effects?.release()
        effects = null
        active.release()
        standby.release()
        super.onDestroy()
    }
}
