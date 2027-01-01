package org.openfy.app

import kotlin.math.roundToInt
import android.content.Context
import android.content.SharedPreferences
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.Virtualizer

internal fun Context.audioPreferences() = getSharedPreferences("audio", Context.MODE_PRIVATE)

internal class Preset(val label: Int, val bass: Int, val treble: Int, vararg val bands: Int)

internal val presets = listOf(
    Preset(R.string.flat, 0, 0, 0, 0, 0, 0, 0),
    Preset(R.string.boosted_bass, 60, 0, 4, 3, 0, 0, 0),
    Preset(R.string.clear_treble, 0, 50, 0, 0, 1, 2, 4),
    Preset(R.string.electronic, 35, 25, 4, 2, -2, 2, 4),
    Preset(R.string.rock, 20, 20, 4, 1, -1, 3, 3),
    Preset(R.string.pop, 10, 15, -1, 2, 4, 2, -1),
    Preset(R.string.vocal, 0, 10, -3, -1, 4, 3, 0)
)

@Suppress("DEPRECATION")
internal class SoundEffects(sessionId: Int) {
    private val equalizer = runCatching { Equalizer(0, sessionId) }.getOrNull()
    private val boost = runCatching { BassBoost(0, sessionId) }.getOrNull()
    private val spatial = runCatching { Virtualizer(0, sessionId) }.getOrNull()

    fun apply(prefs: SharedPreferences) {
        val enabled = prefs.getBoolean("enabled", false)
        val bass = prefs.getInt("bass", 0)
        val treble = prefs.getInt("treble", 0)
        runCatching {
            boost?.apply {
                setStrength((bass * 10).toShort())
                setEnabled(enabled && bass > 0)
            }
        }
        runCatching {
            spatial?.apply {
                setStrength((treble * 5).toShort())
                setEnabled(enabled && treble > 0)
            }
        }
        runCatching {
            equalizer?.apply {
                val range = bandLevelRange
                val count = numberOfBands.toInt()
                for (band in 0 until count) {
                    val slot = (band * 4f / (count - 1).coerceAtLeast(1)).roundToInt()
                    val extra = when (slot) {
                        0 -> bass * 6
                        4 -> treble * 6
                        else -> 0
                    }
                    val level = prefs.getInt("band$slot", 0) * 100 + extra
                    setBandLevel(band.toShort(), level.coerceIn(range[0].toInt(), range[1].toInt()).toShort())
                }
                setEnabled(enabled)
            }
        }
    }

    fun release() {
        listOf(equalizer, boost, spatial).forEach { runCatching { it?.release() } }
    }
}
